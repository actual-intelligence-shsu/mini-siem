import "..//css/404.css";
import heart from "..//assets/404_Heart.svg"
import home from "..//assets/home_button.svg"
import {useNavigate} from 'react-router-dom'

export default function not_found() {

  const navigate = useNavigate();

  return(
    <div className="not-found">
      <div className="heartContainer">
        <img src={heart} className="heartIcon" />
      </div>

      <div className="line"> </div>

      <div className="textContainer">
        <p className="homeText">Oops! Pretty in pink<br />
          but missing a link! The<br />
          page you were looking<br />
          for has moved or no<br />
          longer exists. Let’s<br />
          head back! → <br />
        </p>

        <button onClick={()=> navigate("/dashboard")} className="btn">
          <img src={home} className="homeIcon" />
        </button>
      </div>
  </div>

  )
}
